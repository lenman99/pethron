package de.lennart.embyfuse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forward30
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import de.lennart.embyfuse.data.AbsLibrary
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.produceState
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
import de.lennart.embyfuse.data.AbsItem
import kotlinx.coroutines.delay

fun formatTime(seconds: Double): String {
    val t = seconds.toLong().coerceAtLeast(0)
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun durationLabel(seconds: Double): String {
    val m = (seconds / 60).toInt()
    return if (m >= 60) "${m / 60} Std. ${m % 60} Min." else "$m Min."
}

@Composable
private fun AbsCard(item: AbsItem, onClick: () -> Unit) {
    val abs = LocalContext.current.container.abs
    Column(Modifier.tvFocus().pressClick(onClick)) {
        Box(Modifier.sharedCover("cover-${item.id}").fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(abs.coverUrl(item.id, 600), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (item.progress > 0f && item.progress < 0.99f) LinearProgressIndicator(
                progress = { item.progress }, color = Accent, trackColor = Color(0x88000000),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp),
            )
        }
        Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        item.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SeriesCard(series: de.lennart.embyfuse.data.AbsSeries, onClick: () -> Unit) {
    val abs = LocalContext.current.container.abs
    Column(Modifier.tvFocus().pressClick(onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            val covers = series.books.take(3)
            // Fanned stack of the first covers.
            covers.reversed().forEachIndexed { i, b ->
                val shift = (covers.size - 1 - i) * 16
                AsyncImage(
                    abs.coverUrl(b.id, 300), null,
                    Modifier.align(Alignment.CenterStart).padding(start = shift.dp, end = ((covers.size - 1) * 16 - shift).dp)
                        .fillMaxHeight(0.8f).aspectRatio(1f).clip(RoundedCornerShape(6.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Text(series.name, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        Text("${series.books.size} Bücher", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AudiobooksScreen(onOpen: (String) -> Unit, onSeries: (String, String) -> Unit) {
    val c = LocalContext.current.container
    var libIdx by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    // 0 = Aktuelles, 1 = Bibliothek, 2 = Serien
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }
    val libs by rememberLoad(retry) { c.abs.libraries() }
    val ins = LocalTabInsets.current
    Column(Modifier.fillMaxSize().padding(top = ins.calculateTopPadding())) {
        ScreenTitle("Hörbücher")
        LoadView(libs, onRetry = { retry++ }) { list ->
            val lib = list.getOrNull(libIdx) ?: return@LoadView
            val effTab = if (lib.isPodcast && tab == 2) 1 else tab
            Column(Modifier.fillMaxSize()) {
                if (list.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list.size) { i -> FilterChip(i == libIdx, { libIdx = i }, { Text(list[i].name, fontSize = 15.sp) }) }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val names = if (lib.isPodcast) listOf("Aktuelles", "Bibliothek") else listOf("Aktuelles", "Bibliothek", "Serien")
                    items(names.size) { i -> FilterChip(effTab == i, { tab = i }, { Text(names[i], fontSize = 15.sp) }) }
                }
                when (effTab) {
                    0 -> AbsCurrent(lib, retry, onOpen)
                    1 -> AbsLibraryGrid(lib, retry, onOpen)
                    else -> AbsSeriesGrid(lib, retry, onSeries)
                }
            }
        }
    }
}

@Composable
private fun AbsCurrent(lib: AbsLibrary, retry: Int, onOpen: (String) -> Unit) {
    val c = LocalContext.current.container
    val ins = LocalTabInsets.current
    val playingId = c.audio.now.collectAsState().value?.itemId
    val resume by rememberLoad(retry, playingId) { c.abs.inProgress() }
    val next by rememberLoad(lib.id, retry, playingId) { if (lib.isPodcast) emptyList() else c.abs.nextInSeries(lib.id) }
    val r = (resume as? Load.Ok)?.value.orEmpty()
    val n = (next as? Load.Ok)?.value.orEmpty()
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp + ins.calculateBottomPadding())) {
        if (r.isNotEmpty()) {
            item { SectionTitle("Weiterhören") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(r) { Box(Modifier.width(150.dp)) { AbsCard(it) { onOpen(it.id) } } }
                }
            }
        }
        if (n.isNotEmpty()) {
            item { SectionTitle("Als Nächstes") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(n, key = { it.id }) { Box(Modifier.width(150.dp)) { AbsCard(it) { onOpen(it.id) } } }
                }
            }
        }
        if (r.isEmpty() && n.isEmpty() && resume !is Load.Loading) item {
            Text(
                "Noch nichts begonnen. Such dir in der Bibliothek ein Hörbuch aus.",
                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp,
            )
        }
    }
}

@Composable
private fun AbsLibraryGrid(lib: AbsLibrary, retry: Int, onOpen: (String) -> Unit) {
    val c = LocalContext.current.container
    val ins = LocalTabInsets.current
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val items by rememberLoad(lib.id, query, retry) { c.abs.items(lib.id, query) }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            query, { query = it }, singleLine = true, label = { Text("Suchen") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 16.dp + ins.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (val st = items) {
                is Load.Ok -> items(st.value, key = { it.id }) { AbsCard(it) { onOpen(it.id) } }
                is Load.Err -> item(span = { GridItemSpan(maxLineSpan) }) { Text(st.error.message ?: "Fehler", color = MaterialTheme.colorScheme.error) }
                Load.Loading -> {}
            }
        }
    }
}

@Composable
private fun AbsSeriesGrid(lib: AbsLibrary, retry: Int, onSeries: (String, String) -> Unit) {
    val c = LocalContext.current.container
    val ins = LocalTabInsets.current
    val list by rememberLoad(lib.id, retry) { c.abs.series(lib.id) }
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 16.dp + ins.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (val st = list) {
            is Load.Ok -> {
                if (st.value.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("Keine Serien in dieser Bibliothek.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(st.value, key = { it.id }) { SeriesCard(it) { onSeries(lib.id, it.id) } }
            }
            is Load.Err -> item(span = { GridItemSpan(maxLineSpan) }) { Text(st.error.message ?: "Fehler", color = MaterialTheme.colorScheme.error) }
            Load.Loading -> {}
        }
    }
}

@Composable
fun AudiobookSeriesScreen(libId: String, seriesId: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val c = LocalContext.current.container
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(libId, seriesId, retry) { c.abs.seriesById(libId, seriesId) }
    val playing = c.audio.now.collectAsState().value != null
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        LoadView(state, onRetry = { retry++ }) { s ->
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                        Text(s?.name ?: "Serie", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
                if (s == null) item(span = { GridItemSpan(maxLineSpan) }) { Text("Serie nicht gefunden.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else items(s.books, key = { it.id }) { AbsCard(it) { onOpen(it.id) } }
            }
        }
    }
}

@Composable
fun AudiobookDetailScreen(id: String, onBack: () -> Unit, onPlayer: () -> Unit, onSeries: (String, String) -> Unit) {
    val c = LocalContext.current.container
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(id, retry) { c.abs.detail(id) }
    val err by c.audio.error.collectAsState()
    val playing = c.audio.now.collectAsState().value != null
    var chaptersOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LoadView(state, onRetry = { retry++ }) { d ->
        fun play(episodeId: String? = null, at: Double? = null) { c.audio.start(id, episodeId, at) }
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    AsyncImage(
                        c.abs.coverUrl(id, 600), null,
                        Modifier.sharedCover("cover-$id").width(170.dp).aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.Crop,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(d.item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        d.item.author?.let { Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        d.narrator?.let { Text("Sprecher: $it", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (d.item.duration > 0) Text(durationLabel(d.item.duration), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (d.seriesId != null && d.libraryId != null) Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceVariant)
                        .tvFocus(RoundedCornerShape(50)).clickable { onSeries(d.libraryId, d.seriesId) }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Serie: ${d.seriesLabel.orEmpty()}", fontSize = 15.sp, color = Accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Accent)
                }
                if (!d.item.isPodcast) Button(
                    onClick = { play() }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent),
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Text(if (d.currentTime > 0 && !d.finished) "Fortsetzen bei ${formatTime(d.currentTime)}" else "Abspielen", fontSize = 16.sp)
                }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
                d.description?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        androidx.core.text.HtmlCompat.fromHtml(it, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim(),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Color(0xFFDDDDDD), lineHeight = 24.sp, fontSize = 16.sp,
                    )
                }
            }
            if (d.episodes.isNotEmpty()) {
                item { SectionTitle("Episoden") }
                items(d.episodes, key = { it.id }) { ep ->
                    Row(
                        Modifier.fillMaxWidth().tvFocus().clickable { play(ep.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(ep.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                            Text(
                                listOfNotNull(durationLabel(ep.duration).takeIf { ep.duration > 0 }, if (ep.finished) "Gehört" else null).joinToString(" • "),
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Default.PlayArrow, null)
                    }
                }
            }
            if (d.chapters.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().tvFocus().clickable { chaptersOpen = !chaptersOpen }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Kapitel (${d.chapters.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        val rot by androidx.compose.animation.core.animateFloatAsState(if (chaptersOpen) 180f else 0f, label = "chev")
                        Icon(Icons.Default.ExpandMore, if (chaptersOpen) "Einklappen" else "Ausklappen", Modifier.graphicsLayer { rotationZ = rot })
                    }
                }
                if (chaptersOpen) itemsIndexed(d.chapters) { _, ch ->
                    Row(
                        Modifier.fillMaxWidth().tvFocus().clickable { play(null, ch.start) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(ch.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
                        Text(formatTime(ch.start), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun AudiobookPlayerScreen(onBack: () -> Unit) {
    val c = LocalContext.current.container
    val audio = c.audio
    val now by audio.now.collectAsState()
    val n = now
    if (n == null) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
            Text(audio.error.collectAsState().value ?: "Lädt…", Modifier.align(Alignment.Center))
        }
        return
    }
    val ticker by produceState(Triple(0.0, false, 1f), n) {
        while (true) {
            value = Triple(audio.position(), audio.player.isPlaying || audio.player.playWhenReady, audio.player.playbackParameters.speed)
            delay(500)
        }
    }
    val (pos, playing, speed) = ticker
    var drag by remember { mutableStateOf<Float?>(null) }
    val chapterIdx = n.chapters.indexOfLast { it.start <= pos }
    val chapter = n.chapters.getOrNull(chapterIdx)
    val sleepEnd by audio.sleepEndsAt.collectAsState()
    var speedMenu by remember { mutableStateOf(false) }
    var sleepMenu by remember { mutableStateOf(false) }

    val dragY = remember { androidx.compose.animation.core.Animatable(0f) }
    val dragScope = androidx.compose.runtime.rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize()
            .graphicsLayer { translationY = dragY.value; alpha = 1f - (dragY.value / 1800f).coerceIn(0f, 0.5f) }
            .draggable(
                rememberDraggableState { dragScope.launch { dragY.snapTo((dragY.value + it).coerceAtLeast(0f)) } },
                Orientation.Vertical,
                onDragStopped = { v ->
                    if (dragY.value > 260f || v > 1600f) onBack() else dragScope.launch { dragY.animateTo(0f, androidx.compose.animation.core.spring()) }
                },
            )
            .statusBarsPadding().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.KeyboardArrowDown, "Minimieren", Modifier.size(32.dp)) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { audio.stop(); onBack() }) { Icon(Icons.Default.Close, "Beenden") }
        }
        AsyncImage(
            n.coverUrl, null,
            Modifier.weight(1f, fill = false).sharedCover("player-cover").fillMaxWidth(0.88f).aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Text(n.title, Modifier.padding(top = 16.dp).fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        n.author?.let { Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        chapter?.let { Text(it.title, Modifier.padding(top = 4.dp).fillMaxWidth(), textAlign = TextAlign.Center, color = Accent, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }

        // Slider shows progress within the current chapter; the bar below shows the whole book.
        val cStart = chapter?.start ?: 0.0
        val cEnd = (n.chapters.getOrNull(chapterIdx + 1)?.start ?: n.duration).coerceAtLeast(cStart + 1)
        val cLen = (cEnd - cStart).toFloat()
        val cPos = (pos - cStart).toFloat().coerceIn(0f, cLen)
        Slider(
            value = drag ?: cPos, valueRange = 0f..cLen,
            onValueChange = { drag = it },
            onValueChangeFinished = { drag?.let { audio.seekTo(cStart + it) }; drag = null },
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent),
            modifier = Modifier.padding(top = 12.dp),
        )
        val shown = (drag ?: cPos).toDouble()
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime(shown), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text("-" + formatTime((cLen - shown) / speed), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val total = (pos / n.duration.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
        androidx.compose.material3.LinearProgressIndicator(
            progress = { total }, color = Accent, trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth().height(4.dp).clip(androidx.compose.foundation.shape.CircleShape),
        )
        Text(
            "Gesamt ${(total * 100).toInt()} % · ${durationLabel((n.duration - pos) / speed)} übrig",
            Modifier.padding(top = 4.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { n.chapters.getOrNull(if (pos - (chapter?.start ?: 0.0) > 5) chapterIdx else chapterIdx - 1)?.let { audio.seekTo(it.start) } ?: audio.seekTo(0.0) }) {
                Icon(Icons.Default.SkipPrevious, "Vorheriges Kapitel", Modifier.size(38.dp))
            }
            IconButton(onClick = { audio.skip(-15.0) }) { Icon(Icons.Default.Replay10, "15 s zurück", Modifier.size(44.dp)) }
            IconButton(
                onClick = { audio.toggle() },
                modifier = Modifier.size(84.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Accent),
            ) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Wiedergabe", Modifier.size(48.dp), tint = Color.Black) }
            IconButton(onClick = { audio.skip(30.0) }) { Icon(Icons.Default.Forward30, "30 s vor", Modifier.size(44.dp)) }
            IconButton(onClick = { n.chapters.getOrNull(chapterIdx + 1)?.let { audio.seekTo(it.start) } }) {
                Icon(Icons.Default.SkipNext, "Nächstes Kapitel", Modifier.size(38.dp))
            }
        }
        Row(Modifier.padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { speedMenu = true }) {
                    Icon(Icons.Default.Speed, null, Modifier.size(18.dp)); Text(" ${"%.2g".format(speed)}×")
                }
                DropdownMenu(speedMenu, { speedMenu = false }) {
                    listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { sp ->
                        DropdownMenuItem(text = { Text("${sp}×") }, onClick = { audio.setSpeed(sp); speedMenu = false })
                    }
                }
            }
            Box {
                androidx.compose.material3.OutlinedButton(onClick = { sleepMenu = true }) {
                    Icon(Icons.Default.Bedtime, null, Modifier.size(18.dp))
                    Text(sleepEnd?.let { " ${((it - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1)} Min." } ?: " Timer")
                }
                DropdownMenu(sleepMenu, { sleepMenu = false }) {
                    DropdownMenuItem(text = { Text("Aus") }, onClick = { audio.setSleep(null); sleepMenu = false })
                    listOf(10, 15, 30, 45, 60, 90).forEach { m ->
                        DropdownMenuItem(text = { Text("$m Minuten") }, onClick = { audio.setSleep(m); sleepMenu = false })
                    }
                }
            }
        }
    }
}

/** Compact bar above the navigation while something is playing; swipe up or tap to open the player. */
@Composable
fun MiniPlayer(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val audio = LocalContext.current.container.audio
    val now by audio.now.collectAsState()
    val n = now ?: return
    val playing by produceState(false, n) { while (true) { value = audio.player.playWhenReady; delay(500) } }
    Row(
        modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant)
            .draggable(rememberDraggableState { }, Orientation.Vertical, onDragStopped = { v -> if (v < -500f) onOpen() })
            .tvFocus().clickable(onClick = onOpen).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(n.coverUrl, null, Modifier.sharedCover("player-cover").size(54.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(n.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            n.author?.let { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        IconButton(onClick = { audio.skip(-15.0) }) { Icon(Icons.Default.Replay10, "15 s zurück", Modifier.size(28.dp)) }
        IconButton(onClick = { audio.toggle() }) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Wiedergabe", Modifier.size(32.dp)) }
    }
}
