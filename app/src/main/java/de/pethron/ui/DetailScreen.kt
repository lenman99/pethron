@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package de.pethron.ui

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.pethron.AppContainer
import de.pethron.container
import de.pethron.data.BaseItem
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch

private class DetailData(val item: BaseItem, val seasons: List<BaseItem>)

@Composable
fun DetailScreen(
    itemId: String,
    onBack: () -> Unit,
    onPlay: (id: String, fromStart: Boolean) -> Unit,
) {
    val c = LocalContext.current.container
    val tick by c.refresh.collectAsState()
    var retry by remember { mutableIntStateOf(0) }
    val state by rememberLoad(itemId, tick, retry) {
        val item = c.api.item(itemId)
        val seasons = if (item.type == "Series") c.api.seasons(item.id) else emptyList()
        DetailData(item, seasons)
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        // Placeholder target for the poster morph until the real backdrop is loaded.
        if (state !is Load.Ok) Box(Modifier.fillMaxWidth().then(if (androidx.compose.ui.platform.LocalContext.current.isTv()) Modifier.height(250.dp) else Modifier.aspectRatio(16f / 9f)).containerBounds(itemId).background(MaterialTheme.colorScheme.surfaceVariant))
        LoadView(state, onRetry = { retry++ }) { data ->
            DetailContent(data, c, onBack, onPlay)
        }
    }
}

@Composable
private fun DetailContent(
    data: DetailData,
    c: AppContainer,
    onBack: () -> Unit,
    onPlay: (String, Boolean) -> Unit,
) {
    val actions = LocalItemActions.current
    val item = data.item
    val scope = rememberCoroutineScope()
    var seasonIdx by remember { mutableIntStateOf(0) }
    val seasonId = data.seasons.getOrNull(seasonIdx)?.id
    val episodes by rememberLoad(item.id, seasonId) {
        if (item.type == "Series") c.api.episodes(item.id, seasonId) else emptyList()
    }
    val downloads by c.downloads.entries.collectAsState()
    var versionId by remember(item.id) { mutableStateOf(c.versionChoice[item.id] ?: item.mediaSources.firstOrNull()?.id) }
    val selSource = item.mediaSources.firstOrNull { it.id == versionId } ?: item.mediaSources.firstOrNull()
    var played by remember(item.id) { mutableStateOf(item.userData?.played == true) }

    // Series: resume the next-up episode, otherwise the first one.
    fun playSeries() {
        scope.launch {
            val target = runCatching { c.api.nextUp(item.id, 1).firstOrNull() }.getOrNull()
                ?: runCatching { c.api.episodes(item.id, null).firstOrNull() }.getOrNull()
            if (target != null) onPlay(target.id, false)
        }
    }

    if (item.type == "Movie" || item.type == "Series") ThemeMusic(item.id)

    val tv = androidx.compose.ui.platform.LocalContext.current.isTv()
    // On TV a full 16:9 backdrop would fill the whole screen and push the details out of view.
    val heroShape = if (tv) Modifier.fillMaxWidth().height(250.dp) else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
    Box(Modifier.fillMaxSize()) {
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        // Backdrop stays fixed; content scrolls over it and the image dims gradually.
        val dim = if (listState.firstVisibleItemIndex > 0) 0.85f
            else (listState.firstVisibleItemScrollOffset / 900f).coerceIn(0f, 0.85f)
        Box(heroShape.containerBounds(item.id)) {
            AsyncImage(c.api.backdropUrl(item), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x55000000), Color.Transparent, Bg))
                )
            )
            Box(Modifier.fillMaxSize().background(Bg.copy(alpha = dim)))
        }
        // Logo and details appear once the poster has morphed into the backdrop.
        var revealed by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { kotlinx.coroutines.delay(300); revealed = true }
        val reveal by androidx.compose.animation.core.animateFloatAsState(if (revealed) 1f else 0f, androidx.compose.animation.core.tween(350), label = "reveal")
        val playFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(revealed) { if (revealed && tv) runCatching { playFocus.requestFocus() } }
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 32.dp), modifier = Modifier.graphicsLayer { alpha = reveal }) {
            item { Spacer(heroShape) }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
TitleLogo(item, item.seriesName ?: item.name, maxHeight = 100.dp)
                    if (item.type == "Episode") Text(
                        listOfNotNull(item.episodeLabel, item.name).joinToString(" · "),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val meta = listOfNotNull(
                        item.year?.toString(),
                        item.officialRating,
                        item.runtimeMinutes?.let { "$it Min." },
                        item.rating?.let { "★ %.1f".format(it) },
                    ).joinToString("  •  ")
                    if (meta.isNotEmpty()) Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                    if (item.genres.isNotEmpty()) Text(
                        item.genres.joinToString(", "), fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            onClick = { if (item.type == "Series") playSeries() else onPlay(item.id, false) },
                            colors = ButtonDefaults.buttonColors(containerColor = Accent),
                            modifier = Modifier.focusRequester(playFocus).tvRing(),
                        ) {
                            Icon(Icons.Default.PlayArrow, null)
                            Text(if (item.progress > 0f) "Fortsetzen" else "Abspielen")
                        }
                        if (item.isPlayable && item.progress > 0f) {
                            OutlinedButton(onClick = { onPlay(item.id, true) }, modifier = Modifier.tvRing()) {
                                Icon(Icons.Default.Replay, null); Text("Von vorn")
                            }
                        }
                        if (item.isPlayable) DownloadButton(item, c, selSource, downloads.firstOrNull { it.id == item.id })
                        IconButton(modifier = Modifier.tvRing(), onClick = {
                            scope.launch {
                                runCatching { c.api.setPlayed(item.id, !played) }.onSuccess {
                                    played = !played; c.refresh.value++
                                }
                            }
                        }) {
                            Icon(Icons.Default.Check, "Gesehen", tint = if (played) Accent else Color.Gray)
                        }
                    }
                    if (item.mediaSources.size > 1 && item.type != "Series") {
                        Text("Version", Modifier.padding(top = 12.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyRow(modifier = androidx.compose.ui.Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(item.mediaSources, key = { it.id }) { src ->
                                FilterChip(
                                    selected = src.id == selSource?.id,
                                    onClick = { versionId = src.id; c.versionChoice[item.id] = src.id },
                                    label = { Text(src.label) },
                                    modifier = Modifier.tvFocus(),
                                )
                            }
                        }
                    }
                    val epList = (episodes as? Load.Ok)?.value.orEmpty()
                    val streams = if (item.type == "Series") epList.firstOrNull()?.mediaSources?.firstOrNull()?.mediaStreams.orEmpty()
                    else selSource?.mediaStreams.orEmpty()
                    if (item.type != "BoxSet" && streams.isNotEmpty()) TrackPickers(item, streams, c)
                    item.overview?.takeIf { it.isNotBlank() }?.let {
                        Text(it, modifier = Modifier.padding(top = 14.dp), color = Color(0xFFDDDDDD), lineHeight = 22.sp)
                    }
                    selSource?.let { src ->
                        val audio = src.mediaStreams.filter { it.type == "Audio" }.mapNotNull { it.displayTitle }
                        val subs = src.mediaStreams.filter { it.type == "Subtitle" }.mapNotNull { it.displayTitle }
                        if (audio.isNotEmpty()) InfoBlock("Audio", audio.joinToString("\n"))
                        if (subs.isNotEmpty()) InfoBlock("Untertitel", subs.joinToString("\n"))
                    }
                }
            }
            val cast = item.people.filter { it.type == "Director" || it.type == "Actor" || it.type == "GuestStar" || it.type == "Writer" }
                .sortedBy { when (it.type) { "Director" -> 0; "Actor" -> 1; "GuestStar" -> 2; else -> 3 } }
                .distinctBy { it.id }.take(30)
            if (cast.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = 16.dp)) {
                        SectionTitle("Besetzung & Crew")
                        LazyRow(modifier = androidx.compose.ui.Modifier.focusRestorer(), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(cast, key = { it.id }) { p -> PersonCard(p, c) { actions?.person?.invoke(p.id, p.name) } }
                        }
                    }
                }
            }
            if (item.type == "Series") {
                item {
                    LazyRow(
                        Modifier.padding(top = 16.dp), contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(data.seasons.size) { i ->
                            FilterChip(
                                selected = i == seasonIdx, onClick = { seasonIdx = i },
                                label = { Text(data.seasons[i].name) },
                                modifier = Modifier.tvFocus(),
                            )
                        }
                    }
                }
                val eps = (episodes as? Load.Ok)?.value.orEmpty()
                items(eps, key = { it.id }) { ep ->
                    EpisodeRow(ep, c, downloads.firstOrNull { it.id == ep.id }, Modifier.animateItem(), onClick = { onPlay(ep.id, false) }, onLongClick = { actions?.open?.invoke(ep) })
                }
            }
        }
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(4.dp).background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape).tvRing().onFocusChanged {
            if (it.isFocused) scope.launch { listState.animateScrollToItem(0) }
        }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = Color.White)
        }
        var menu by remember { mutableStateOf(false) }
        Box(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(4.dp)) {
            IconButton(onClick = { menu = true }, modifier = Modifier.background(Color(0x99000000), androidx.compose.foundation.shape.CircleShape).tvRing().onFocusChanged {
                if (it.isFocused) scope.launch { listState.animateScrollToItem(0) }
            }) { Icon(Icons.Default.MoreVert, "Menü", tint = Color.White) }
            ItemMenu(item, menu, { menu = false })
        }
    }
}

@Composable
private fun InfoBlock(title: String, text: String) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DownloadButton(
    item: BaseItem, c: AppContainer, source: de.pethron.data.MediaSource?, entry: de.pethron.data.DownloadEntry?,
) {
    when {
        entry == null -> IconButton(
            onClick = { if (source != null) c.downloads.enqueue(item, source, c.api.posterUrl(item, 300)) },
            enabled = source != null, modifier = Modifier.tvRing(),
        ) { Icon(Icons.Default.Download, "Herunterladen") }
        entry.done -> IconButton(onClick = { c.downloads.remove(item.id) }, modifier = Modifier.tvRing()) {
            Icon(Icons.Default.Delete, "Download löschen", tint = Accent)
        }
        else -> IconButton(onClick = { c.downloads.remove(item.id) }, modifier = Modifier.tvRing()) {
            Icon(Icons.Default.Close, "Download abbrechen", tint = Accent)
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun EpisodeRow(
    ep: BaseItem, c: AppContainer, entry: de.pethron.data.DownloadEntry?, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth().tvFocus(RoundedCornerShape(8.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(c.api.landscapeUrl(ep, 400), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (ep.progress > 0f && ep.userData?.played != true) LinearProgressIndicator(
                progress = { ep.progress }, color = Accent, trackColor = Color(0x88000000),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                "${ep.indexNumber ?: ""}. ${ep.name}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
            )
            Text(
                listOfNotNull(ep.runtimeMinutes?.let { "$it Min." }, if (ep.userData?.played == true) "Gesehen" else null).joinToString(" • "),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val src = ep.mediaSources.firstOrNull()
        when {
            entry == null -> IconButton(
                onClick = { if (src != null) c.downloads.enqueue(ep, src, c.api.posterUrl(ep, 300)) },
                enabled = src != null,
            ) { Icon(Icons.Default.Download, "Herunterladen", Modifier.size(22.dp)) }
            entry.done -> IconButton(onClick = { c.downloads.remove(ep.id) }) {
                Icon(Icons.Default.Delete, "Löschen", Modifier.size(22.dp), tint = Accent)
            }
            else -> IconButton(onClick = { c.downloads.remove(ep.id) }) {
                Icon(Icons.Default.Close, "Abbrechen", Modifier.size(22.dp), tint = Accent)
            }
        }
    }
}

@Composable
private fun TrackPickers(item: BaseItem, streams: List<de.pethron.data.MediaStream>, c: AppContainer) {
    val series = item.type == "Series"
    var choice by remember(item.id) { mutableStateOf(c.choices[item.id] ?: PlaybackChoice()) }
    fun update(n: PlaybackChoice) { choice = n; c.choices[item.id] = n }

    val plan = resolveTracks(streams, choice)
    val audios = streams.filter { it.type == "Audio" }
    val subs = streams.filter { it.type == "Subtitle" }
    val audioSel = audios.firstOrNull { it.index == plan.audio } ?: audios.firstOrNull { it.isDefault } ?: audios.firstOrNull()
    val subSel = subs.firstOrNull { it.index == plan.sub }
    var audioMenu by remember { mutableStateOf(false) }
    var subMenu by remember { mutableStateOf(false) }

    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (audios.isNotEmpty()) Box {
            OutlinedButton(onClick = { audioMenu = true }, modifier = Modifier.tvRing()) {
                Text("Ton: ${audioSel?.let { streamLabel(it, 0) } ?: "–"}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
            }
            DropdownMenu(audioMenu, { audioMenu = false }) {
                audios.forEachIndexed { k, st ->
                    DropdownMenuItem(
                        text = { Text((if (st.index == audioSel?.index) "• " else "") + streamLabel(st, k)) },
                        onClick = {
                            audioMenu = false
                            update(if (series) choice.copy(audioLang = languageCode(st.language), audioIndex = null)
                            else choice.copy(audioIndex = st.index, audioLang = null))
                        },
                    )
                }
            }
        }
        Box {
            OutlinedButton(onClick = { subMenu = true }, modifier = Modifier.tvRing()) {
                Text("Untertitel: ${subSel?.let { streamLabel(it, 0) } ?: "Aus"}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
            }
            DropdownMenu(subMenu, { subMenu = false }) {
                DropdownMenuItem(
                    text = { Text((if (subSel == null) "• " else "") + "Aus") },
                    onClick = { subMenu = false; update(if (series) choice.copy(subLang = "", subIndex = null) else choice.copy(subIndex = -1, subLang = null)) },
                )
                subs.forEachIndexed { k, st ->
                    // On a series only text subtitles can be applied across episodes by language.
                    if (series && st.language == null) return@forEachIndexed
                    DropdownMenuItem(
                        text = { Text((if (st.index == subSel?.index) "• " else "") + streamLabel(st, k) + if (!isTextSub(st)) "  (eingebrannt)" else "") },
                        onClick = {
                            subMenu = false
                            update(if (series) choice.copy(subLang = languageCode(st.language) ?: "", subIndex = null)
                            else choice.copy(subIndex = st.index, subLang = null))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonCard(p: de.pethron.data.Person, c: AppContainer, onClick: () -> Unit) {
    Column(Modifier.width(96.dp).tvFocus().clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(80.dp).clip(androidx.compose.foundation.shape.CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (p.imageTag != null) AsyncImage(
                c.api.imageUrl(p.id, "Primary", p.imageTag, 200), p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            ) else Text(p.name.take(1), fontSize = 28.sp)
        }
        Text(p.name, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        val sub = if (p.type == "Director") "Regie" else if (p.type == "Writer") "Drehbuch" else p.role
        if (!sub.isNullOrBlank()) Text(sub, fontSize = 10.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
